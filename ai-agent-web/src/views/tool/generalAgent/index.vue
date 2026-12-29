<template>
  <div class="app-container">
    <el-card v-loading="loading" shadow="never">
      <div slot="header" class="clearfix">
        <span>通用智能体设置</span>
        <el-button style="float: right; padding: 3px 0" type="text"
                   :disabled="agent.status !== 'open' || !agent.enabled" @click="openPublishDetail">查看发布详情</el-button>
      </div>

      <el-form ref="form" :model="form" :rules="rules" label-width="140px" style="max-width: 760px">
        <el-form-item label="唯一标识">
          <el-input :value="agent.uniqueKey" disabled />
        </el-form-item>
        <el-form-item label="智能体类型">
          <el-tag type="success" size="mini">{{ agent.agentType || 'GENERAL' }}</el-tag>
          <el-tag style="margin-left: 8px" size="mini">{{ agent.scopeMode || 'DYNAMIC' }}</el-tag>
          <el-tag style="margin-left: 8px" :type="agent.status === 'open' ? 'success' : 'info'" size="mini">
            {{ agent.status === 'open' ? '已发布' : '未发布' }}
          </el-tag>
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" maxlength="50" show-word-limit placeholder="通用知识问答" />
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" active-text="启用" inactive-text="停用" />
          <span class="tip">停用后 Web 与 API 均不可用</span>
        </el-form-item>
        <el-form-item label="发布状态">
          <el-switch v-model="form.status" active-value="open" inactive-value="close"
                     active-text="已发布" inactive-text="未发布" />
          <span class="tip">发布后开放发布详情页与三方 API；需同时启用</span>
        </el-form-item>
        <el-form-item label="默认对话模型">
          <el-select v-model="form.defaultModelId" clearable filterable placeholder="不设置则使用平台默认模型" style="width: 100%">
            <el-option
              v-for="m in chatModels"
              :key="m.id"
              :label="m.modelName + (m.multimodal ? '（多模态）' : '') + (m.status === '1' ? '' : '（未启用）')"
              :value="m.id"
            />
          </el-select>
          <span v-if="form.defaultModelId && !isSelectedModelMultimodal()" class="tip">当前模型未开启多模态：工作模式将禁用 analyze_image，图片将走 OCR。</span>
        </el-form-item>
        <el-form-item label="追加系统提示词">
          <el-input v-model="form.systemPrompt" type="textarea" :rows="5" placeholder="追加在平台基础规则之后，平台引用与禁止编造规则不可覆盖" />
        </el-form-item>
        <el-form-item label="联网检索">
          <el-switch v-model="form.webSearchEnabled" active-text="开放" inactive-text="关闭" />
          <span class="tip">关闭后前端不展示联网开关，服务端强制关闭</span>
        </el-form-item>
        <el-form-item label="联网检索默认状态">
          <el-switch v-model="form.webSearchDefault" :disabled="!form.webSearchEnabled" active-text="默认开" inactive-text="默认关" />
        </el-form-item>
        <el-form-item label="包含共享知识库">
          <el-switch v-model="form.includeShared" active-text="包含" inactive-text="不包含" />
          <span class="tip">包含共享给本部门的知识库；无部门用户仍为空范围</span>
        </el-form-item>
        <el-form-item label="单次最多选择知识库">
          <el-input-number v-model="form.maxKbIds" :min="1" :max="500" controls-position="right" />
          <span class="tip">仅限制显式 ID 数组；默认全部受平台硬上限 {{ hardLimit }} 保护</span>
        </el-form-item>
        <el-form-item label="工作模式">
          <el-switch v-model="form.workModeEnabled" active-text="开放" inactive-text="关闭" @change="onWorkModeChange" />
          <span class="tip">开放后具备 know:general:work 的用户可使用工作台</span>
        </el-form-item>
        <el-form-item label="定时任务">
          <el-switch v-model="form.scheduleEnabled" :disabled="!form.workModeEnabled" active-text="开放" inactive-text="关闭" />
          <span class="tip">开放后具备 know:general:work 的用户可创建通用工作模式定时任务</span>
        </el-form-item>
        <el-form-item label="工作模式工具策略">
          <el-select v-model="form.workModeToolPolicy" style="width: 220px">
            <el-option label="远程沙箱（推荐）" value="REMOTE_SANDBOX" />
            <el-option label="禁用工具" value="DISABLED" />
          </el-select>
          <span class="tip">首期不开放 MCP；技能使用用户已启用实例</span>
        </el-form-item>
        <el-form-item label="强制远程执行器">
          <el-switch v-model="form.workModeRequireRemoteExecutor" disabled active-text="是" inactive-text="否" />
          <span class="tip">工作模式不允许本地 shell</span>
        </el-form-item>
        <el-form-item label="单用户并发上限">
          <el-input-number v-model="form.workModeMaxConcurrentRuns" :min="1" :max="20" controls-position="right" />
        </el-form-item>
        <el-form-item label="全局并发上限">
          <el-input-number v-model="form.workModeGlobalMaxConcurrentRuns" :min="1" :max="200" controls-position="right" />
        </el-form-item>
        <el-form-item label="单会话磁盘配额">
          <el-input-number v-model="form.workModeMaxSessionDiskBytes" :min="1048576" :step="1048576" controls-position="right" />
          <span class="tip">单位：字节；默认 512MB</span>
        </el-form-item>
        <el-form-item label="单用户磁盘配额">
          <el-input-number v-model="form.workModeMaxUserDiskBytes" :min="1048576" :step="1048576" controls-position="right" />
          <span class="tip">单位：字节；默认 2GB</span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
          <el-button @click="loadConfig">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script>
import { getGeneralAgentConfig, updateGeneralAgentConfig } from '@/api/generalAgent'
import { listModel } from '@/api/tool/model'

export default {
  name: 'GeneralAgentConfig',
  data () {
    return {
      loading: false,
      saving: false,
      agent: {},
      hardLimit: 200,
      chatModels: [],
      form: {
        name: '',
        description: '',
        enabled: false,
        status: 'close',
        defaultModelId: null,
        systemPrompt: '',
        webSearchEnabled: false,
        webSearchDefault: false,
        includeShared: true,
        maxKbIds: 20,
        workModeEnabled: false,
        scheduleEnabled: false,
        workModeToolPolicy: 'REMOTE_SANDBOX',
        workModeRequireRemoteExecutor: true,
        workModeMaxConcurrentRuns: 1,
        workModeGlobalMaxConcurrentRuns: 10,
        workModeMaxSessionDiskBytes: 536870912,
        workModeMaxUserDiskBytes: 2147483648
      },
      rules: {
        name: [{ required: true, message: '名称不能为空', trigger: 'blur' }]
      }
    }
  },
  created () {
    this.loadConfig()
    this.loadChatModels()
  },
  methods: {
    isSelectedModelMultimodal () {
      const model = this.chatModels.find(m => String(m.id) === String(this.form.defaultModelId))
      return !!(model && model.multimodal)
    },
    loadConfig () {
      this.loading = true
      getGeneralAgentConfig().then(res => {
        const data = res.data || {}
        this.agent = data
        this.hardLimit = data.accessibleKbHardLimit || 200
        this.form = {
          name: data.name || '',
          description: data.description || '',
          enabled: !!data.enabled,
          status: data.status || 'close',
          defaultModelId: data.defaultModelId || null,
          systemPrompt: data.systemPrompt || '',
          webSearchEnabled: !!data.webSearchEnabled,
          webSearchDefault: !!data.webSearchDefault,
          includeShared: data.includeShared !== false,
          maxKbIds: data.maxKbIds || 20,
          workModeEnabled: !!data.workModeEnabled,
          scheduleEnabled: !!data.scheduleEnabled,
          workModeToolPolicy: data.workModeToolPolicy || 'REMOTE_SANDBOX',
          workModeRequireRemoteExecutor: data.workModeRequireRemoteExecutor !== false,
          workModeMaxConcurrentRuns: data.workModeMaxConcurrentRuns || 1,
          workModeGlobalMaxConcurrentRuns: data.workModeGlobalMaxConcurrentRuns || 10,
          workModeMaxSessionDiskBytes: data.workModeMaxSessionDiskBytes || 536870912,
          workModeMaxUserDiskBytes: data.workModeMaxUserDiskBytes || 2147483648
        }
      }).finally(() => {
        this.loading = false
      })
    },
    loadChatModels () {
      listModel({ pageNum: 1, pageSize: 200, modelType: 'chat' }).then(res => {
        const rows = (res && res.rows) || []
        this.chatModels = rows.filter(m => m.modelType === 'chat')
      }).catch(() => {})
    },
    onWorkModeChange (value) {
      if (!value) this.form.scheduleEnabled = false
    },
    handleSave () {
      this.$refs.form.validate(valid => {
        if (!valid) return
        this.saving = true
        const payload = {
          ...this.form
        }
        updateGeneralAgentConfig(payload).then(() => {
          this.$modal.msgSuccess('保存成功')
          this.loadConfig()
        }).finally(() => {
          this.saving = false
        })
      })
    },
    openPublishDetail () {
      if (!this.agent.uniqueKey) return
      window.open('/publish/agent/' + this.agent.uniqueKey + '/detail', '_blank')
    }
  }
}
</script>

<style scoped>
.tip {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}
</style>
