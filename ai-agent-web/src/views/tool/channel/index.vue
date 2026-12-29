<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="88px">
      <el-form-item label="渠道名称" prop="channelName">
        <el-input v-model="queryParams.channelName" placeholder="渠道名称" clearable @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="状态" prop="status">
        <el-select v-model="queryParams.status" placeholder="状态" clearable>
          <el-option label="停用" value="0" />
          <el-option label="启用" value="1" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button type="primary" plain icon="el-icon-plus" size="mini" @click="handleAdd" v-hasPermi="['tool:channel:add']">新增</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button type="success" plain icon="el-icon-edit" size="mini" :disabled="single" @click="handleUpdate" v-hasPermi="['tool:channel:edit']">修改</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button type="danger" plain icon="el-icon-delete" size="mini" :disabled="multiple" @click="handleDelete" v-hasPermi="['tool:channel:remove']">删除</el-button>
      </el-col>
      <right-toolbar :showSearch.sync="showSearch" @queryTable="getList"></right-toolbar>
    </el-row>

    <el-table v-table-fit v-loading="loading" :data="channelList" @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="50" align="center" />
      <el-table-column label="渠道名称" prop="channelName" min-width="120" show-overflow-tooltip />
      <el-table-column label="类型" prop="channelType" width="90" align="center">
        <template slot-scope="scope">
          <dict-tag v-if="dict.type.ai_channel_type" :options="dict.type.ai_channel_type" :value="scope.row.channelType" />
          <span v-else>{{ scope.row.channelType }}</span>
        </template>
      </el-table-column>
      <el-table-column label="接入方式" prop="accessMode" width="108" align="center">
        <template slot-scope="scope">
          <span>{{ accessModeLabel(scope.row.accessMode) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="智能体" prop="agentName" min-width="120" show-overflow-tooltip />
      <el-table-column label="联网" prop="webSearchEnabled" width="72" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.webSearchEnabled === '1'" type="success" size="mini">开</el-tag>
          <el-tag v-else type="info" size="mini">关</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="流式" width="76" align="center">
        <template slot-scope="scope">
          <template v-for="s in [feishuStreamInfo(scope.row)]">
            <el-tag v-if="s.feishu" :key="'stream-on'" :type="s.on ? 'success' : 'info'" size="mini">{{ s.on ? '开' : '关' }}</el-tag>
            <span v-else :key="'stream-na'">—</span>
          </template>
        </template>
      </el-table-column>
      <el-table-column label="流式方式" width="112" align="center" show-overflow-tooltip>
        <template slot-scope="scope">
          <template v-for="s in [feishuStreamInfo(scope.row)]">
            <span :key="'stream-mode'">{{ s.feishu ? s.modeText : '—' }}</span>
          </template>
        </template>
      </el-table-column>
      <el-table-column label="状态" prop="status" width="88" align="center">
        <template slot-scope="scope">
          <el-switch
            v-model="scope.row.status"
            active-value="1"
            inactive-value="0"
            @change="handleStatusChange(scope.row)"
            v-hasPermi="['tool:channel:edit']"
          />
        </template>
      </el-table-column>
      <el-table-column label="创建时间" prop="createTime" width="168" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.createTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" align="center" width="130" class-name="small-padding fixed-width">
        <template slot-scope="scope">
          <el-button size="mini" type="text" icon="el-icon-edit" @click="handleUpdate(scope.row)" v-hasPermi="['tool:channel:edit']">修改</el-button>
          <el-button size="mini" type="text" icon="el-icon-delete" @click="handleDelete(scope.row)" v-hasPermi="['tool:channel:remove']">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination
      v-show="total > 0"
      :total="total"
      :page.sync="queryParams.pageNum"
      :limit.sync="queryParams.pageSize"
      @pagination="getList"
    />

    <el-dialog :title="title" :visible.sync="open" width="680px" append-to-body :close-on-click-modal="false">
      <el-form ref="form" :model="form" :rules="rules" label-width="108px">
        <el-form-item label="渠道名称" prop="channelName">
          <el-input v-model="form.channelName" placeholder="展示名称" />
        </el-form-item>
        <el-form-item label="渠道类型" prop="channelType">
          <el-select v-model="form.channelType" placeholder="请选择" style="width: 100%">
            <el-option v-for="d in (dict.type.ai_channel_type || [])" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="接入方式" prop="accessMode">
          <el-radio-group v-model="form.accessMode">
            <el-radio label="im_bot">聊天框（机器人，长连接）</el-radio>
            <el-radio label="h5_app">应用跳转（H5，无长连接）</el-radio>
          </el-radio-group>
          <span class="el-form-item__tip" style="display: block; margin-top: 6px; color: #909399; font-size: 12px; line-height: 1.4">
            聊天框：飞书 IM 内 @ 机器人对话；应用跳转：飞书 App 打开 H5 聊天页。同一智能体可配置多条应用跳转（不同 AppId），语音凭据按 URL 中的 app_id 自动匹配。
          </span>
        </el-form-item>
        <el-form-item label="绑定智能体" prop="agentId">
          <el-select v-model="form.agentId" placeholder="请选择智能体" filterable style="width: 100%">
            <el-option v-for="a in agentOptions" :key="a.id" :label="a.name + ' (' + a.uniqueKey + ')'" :value="a.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="联网检索" prop="webSearchEnabled">
          <el-radio-group v-model="form.webSearchEnabled">
            <el-radio label="0">关闭</el-radio>
            <el-radio label="1">开启</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="飞书 App ID" prop="feishuAppId">
          <el-input v-model="form.feishuAppId" placeholder="cli_xxx" />
        </el-form-item>
        <el-form-item label="飞书 App Secret" prop="feishuAppSecret">
          <el-input
            v-if="form.secretMasked"
            :value="form.secretMasked"
            readonly
            style="margin-bottom: 8px"
          />
          <el-input
            v-model="form.feishuAppSecret"
            type="password"
            show-password
            :placeholder="form.id ? (form.secretMasked ? '留空则不修改密钥' : '请输入 App Secret') : '请输入 App Secret'"
          />
          <span v-if="form.secretMasked" class="el-form-item__tip" style="display: block; margin-top: 6px; color: #909399; font-size: 12px; line-height: 1.4">
            已为脱敏展示，完整密钥不会回传；若需更换密钥请仅在下方输入新值。
          </span>
        </el-form-item>
        <template v-if="form.channelType === 'feishu' && form.accessMode === 'im_bot'">
          <el-form-item label="机器人 open_id" prop="feishuBotOpenId">
            <el-input v-model="form.feishuBotOpenId" placeholder="可选，群聊 @ 校验用；不填则启动后自动拉取" clearable />
          </el-form-item>
          <el-form-item label="回复格式" prop="richTextEnabled">
            <el-radio-group v-model="form.richTextEnabled">
              <el-radio :label="true">富文本（post，支持 Markdown）</el-radio>
              <el-radio :label="false">纯文本</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="流式回复" prop="streamReplyEnabled">
            <el-switch v-model="form.streamReplyEnabled" active-text="开启" inactive-text="关闭" />
          </el-form-item>
          <el-form-item v-show="form.streamReplyEnabled" label="流式方式" prop="streamReplyMode">
            <el-select v-model="form.streamReplyMode" placeholder="请选择" style="width: 100%">
              <el-option label="CardKit 流式卡片（推荐）" value="cardkit" />
              <el-option label="编辑同一条 IM 文本（约 20 次上限）" value="im_message" />
            </el-select>
            <span class="el-form-item__tip" style="display: block; margin-top: 6px; color: #909399; font-size: 12px; line-height: 1.4">
              需飞书应用开通「创建与更新卡片」权限；IM 编辑方式受单条消息编辑次数限制。
            </span>
          </el-form-item>
          <el-form-item label="文档编辑器地址" prop="editorBaseUrl">
            <el-input v-model="form.editorBaseUrl" placeholder="默认 http://106.120.201.126:14961/editor" clearable />
            <span class="el-form-item__tip" style="display: block; margin-top: 6px; color: #909399; font-size: 12px; line-height: 1.4">
              文末「参考来源」将拼为可点击链接：上述地址 + ?id=知识库文档ID（与 Web 端编辑器一致）。
            </span>
          </el-form-item>
        </template>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="可选" />
        </el-form-item>
        <el-form-item label="启用" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio label="0">否</el-radio>
            <el-radio label="1">是</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button type="primary" @click="submitForm">确 定</el-button>
        <el-button @click="cancel">取 消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listChannel, getChannel, addChannel, updateChannel, delChannel, changeChannelStatus } from '@/api/tool/channel'
import { list_agent } from '@/api/knowledgeBaseManagement'

export default {
  name: 'ExternalChannel',
  dicts: ['ai_channel_type'],
  data() {
    return {
      loading: true,
      ids: [],
      single: true,
      multiple: true,
      showSearch: true,
      total: 0,
      channelList: [],
      agentOptions: [],
      title: '',
      open: false,
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        channelName: undefined,
        status: undefined
      },
      form: {},
      rules: {
        channelName: [{ required: true, message: '请输入渠道名称', trigger: 'blur' }],
        channelType: [{ required: true, message: '请选择渠道类型', trigger: 'change' }],
        accessMode: [{ required: true, message: '请选择接入方式', trigger: 'change' }],
        agentId: [{ required: true, message: '请选择智能体', trigger: 'change' }],
        feishuAppId: [{ required: true, message: '请输入飞书 App ID', trigger: 'blur' }],
      }
    }
  },
  created() {
    this.loadAgents()
    this.getList()
  },
  methods: {
    loadAgents() {
      list_agent({ pageNum: 1, pageSize: 500 }).then(res => {
        this.agentOptions = res.rows || []
      })
    },
    getList() {
      this.loading = true
      listChannel(this.queryParams).then(response => {
        this.channelList = response.rows
        this.total = Number(response.total)
        this.loading = false
      })
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.resetForm('queryForm')
      this.handleQuery()
    },
    handleSelectionChange(selection) {
      this.ids = selection.map(item => item.id)
      this.single = selection.length !== 1
      this.multiple = !selection.length
    },
    accessModeLabel (mode) {
      if (mode === 'h5_app') return '应用跳转'
      return '聊天框'
    },
    /** 列表展示：解析飞书 config 中的流式开关与方式（与后端默认一致：未配置视为开启 + CardKit） */
    feishuStreamInfo(row) {
      if (!row || row.channelType !== 'feishu' || row.accessMode === 'h5_app') {
        return { feishu: false, on: true, modeText: '—' }
      }
      let on = true
      let modeText = 'CardKit'
      if (row.config) {
        try {
          const cfg = JSON.parse(row.config)
          on = cfg.streamReplyEnabled !== false
          modeText = !on ? '—' : (cfg.streamReplyMode === 'im_message' ? 'IM 文本' : 'CardKit')
        } catch (e) {
          /* 保持默认 */
        }
      }
      return { feishu: true, on, modeText }
    },
    handleAdd() {
      this.reset()
      this.open = true
      this.title = '新增外部渠道'
    },
    handleUpdate(row) {
      const id = row.id || this.ids[0]
      getChannel(id).then(res => {
        const data = res.data
        this.form = {
          id: data.id,
          channelName: data.channelName,
          channelType: data.channelType,
          accessMode: data.accessMode === 'h5_app' ? 'h5_app' : 'im_bot',
          agentId: data.agentId,
          webSearchEnabled: data.webSearchEnabled || '0',
          status: data.status || '0',
          remark: data.remark,
          feishuAppId: '',
          feishuAppSecret: '',
          secretMasked: '',
          feishuBotOpenId: '',
          richTextEnabled: true,
          streamReplyEnabled: true,
          streamReplyMode: 'cardkit',
          editorBaseUrl: ''
        }
        try {
          const cfg = data.config ? JSON.parse(data.config) : {}
          this.form.feishuAppId = cfg.appId || ''
          const sec = cfg.appSecret != null ? String(cfg.appSecret) : ''
          // 详情接口会对 Secret 脱敏为前4位+****，此处仅用于只读展示，不填入下方密码框
          if (sec.includes('****')) {
            this.form.secretMasked = sec
            this.form.feishuAppSecret = ''
          } else if (sec) {
            this.form.feishuAppSecret = sec
          }
          this.form.feishuBotOpenId = cfg.botOpenId != null ? String(cfg.botOpenId) : ''
          this.form.richTextEnabled = cfg.richTextEnabled !== false
          this.form.streamReplyEnabled = cfg.streamReplyEnabled !== false
          this.form.streamReplyMode = cfg.streamReplyMode === 'im_message' ? 'im_message' : 'cardkit'
          this.form.editorBaseUrl = cfg.editorBaseUrl != null ? String(cfg.editorBaseUrl) : ''
        } catch (e) {}
        this.open = true
        this.title = '修改外部渠道'
      })
    },
    handleDelete(row) {
      const ids = row.id || this.ids
      this.$modal.confirm('是否确认删除？').then(() => {
        return delChannel(ids)
      }).then(() => {
        this.getList()
        this.$modal.msgSuccess('删除成功')
      }).catch(() => {})
    },
    handleStatusChange(row) {
      const text = row.status === '1' ? '启用' : '停用'
      this.$modal.confirm('确认要「' + text + '」渠道「' + row.channelName + '」吗？').then(() => {
        return changeChannelStatus({ id: row.id, status: row.status })
      }).then(() => {
        this.$modal.msgSuccess(text + '成功')
      }).catch(() => {
        row.status = row.status === '1' ? '0' : '1'
      })
    },
    reset() {
      this.form = {
        id: undefined,
        channelName: undefined,
        channelType: 'feishu',
        accessMode: 'im_bot',
        agentId: undefined,
        webSearchEnabled: '0',
        status: '0',
        remark: undefined,
        feishuAppId: '',
        feishuAppSecret: '',
        secretMasked: '',
        feishuBotOpenId: '',
        richTextEnabled: true,
        streamReplyEnabled: true,
        streamReplyMode: 'cardkit',
        editorBaseUrl: ''
      }
      this.resetForm('form')
    },
    cancel() {
      this.open = false
      this.reset()
    },
    submitForm() {
      this.$refs['form'].validate(valid => {
        if (!valid) return
        if (!this.form.id && !this.form.feishuAppSecret) {
          this.$modal.msgError('请填写飞书 App Secret')
          return
        }
        const feishuCfg = {
          appId: this.form.feishuAppId,
          appSecret: this.form.feishuAppSecret
        }
        if (this.form.channelType === 'feishu' && this.form.accessMode === 'im_bot') {
          const oid = (this.form.feishuBotOpenId || '').trim()
          if (oid) {
            feishuCfg.botOpenId = oid
          }
          feishuCfg.richTextEnabled = this.form.richTextEnabled !== false
          feishuCfg.streamReplyEnabled = !!this.form.streamReplyEnabled
          if (this.form.streamReplyEnabled) {
            feishuCfg.streamReplyMode = this.form.streamReplyMode === 'im_message' ? 'im_message' : 'cardkit'
          }
          const ed = (this.form.editorBaseUrl || '').trim()
          if (ed) {
            feishuCfg.editorBaseUrl = ed
          }
        }
        const payload = {
          id: this.form.id,
          channelName: this.form.channelName,
          channelType: this.form.channelType,
          accessMode: this.form.accessMode || 'im_bot',
          agentId: this.form.agentId,
          webSearchEnabled: this.form.webSearchEnabled,
          status: this.form.status,
          remark: this.form.remark,
          config: JSON.stringify(feishuCfg)
        }
        const req = this.form.id ? updateChannel(payload) : addChannel(payload)
        req.then(() => {
          this.$modal.msgSuccess(this.form.id ? '修改成功' : '新增成功')
          this.open = false
          this.getList()
        })
      })
    }
  }
}
</script>
