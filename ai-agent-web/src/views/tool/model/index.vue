<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="80px" class="model-query-form">
      <el-form-item label="模型名称" prop="modelName">
        <el-input
          v-model="queryParams.modelName"
          placeholder="请输入模型名称"
          clearable
          @keyup.enter.native="handleQuery"
        />
      </el-form-item>
      <el-form-item label="模型类型" prop="modelType">
        <el-select v-model="queryParams.modelType" placeholder="请选择" clearable>
          <el-option
            v-for="dict in dict.type.ai_model_type"
            :key="dict.value"
            :label="dict.label"
            :value="dict.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="状态" prop="status">
        <el-select v-model="queryParams.status" placeholder="请选择" clearable>
          <el-option
            v-for="dict in dict.type.ai_model_status"
            :key="dict.value"
            :label="dict.label"
            :value="dict.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button
          type="primary"
          plain
          icon="el-icon-plus"
          size="mini"
          @click="handleAdd"
          v-hasPermi="['tool:model:add']"
        >新增</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="success"
          plain
          icon="el-icon-edit"
          size="mini"
          :disabled="single"
          @click="handleUpdate"
          v-hasPermi="['tool:model:edit']"
        >修改</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="danger"
          plain
          icon="el-icon-delete"
          size="mini"
          :disabled="multiple"
          @click="handleDelete"
          v-hasPermi="['tool:model:remove']"
        >删除</el-button>
      </el-col>
      <right-toolbar :showSearch.sync="showSearch" @queryTable="getList"></right-toolbar>
    </el-row>

    <el-table
      v-table-fit
      v-loading="loading"
      :data="modelList"
      @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="50" align="center" />
      <el-table-column label="序号" type="index" width="60" align="center">
        <template slot-scope="scope">
          <span>{{ (queryParams.pageNum - 1) * queryParams.pageSize + scope.$index + 1 }}</span>
        </template>
      </el-table-column>
      <el-table-column label="模型名称" align="center" prop="modelName" :show-overflow-tooltip="true" min-width="96" />
      <el-table-column label="API 地址" align="center" prop="modelUrl" :show-overflow-tooltip="true" min-width="128" />
      <el-table-column label="服务商" align="center" prop="providerName" width="90">
        <template slot-scope="scope">
          <dict-tag :options="dict.type.ai_model_provider" :value="scope.row.providerName"/>
        </template>
      </el-table-column>
      <el-table-column label="模型类型" align="center" prop="modelType" width="90">
        <template slot-scope="scope">
          <dict-tag :options="dict.type.ai_model_type" :value="scope.row.modelType"/>
        </template>
      </el-table-column>
      <el-table-column label="多模态" align="center" prop="multimodal" width="80">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.multimodal" type="success" size="mini">是</el-tag>
          <span v-else>否</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" align="center" prop="status" width="88">
        <template slot-scope="scope">
          <el-switch
            v-model="scope.row.status"
            active-value="1"
            inactive-value="0"
            @change="handleStatusChange(scope.row)"
            v-hasPermi="['tool:model:edit']"
          />
        </template>
      </el-table-column>
      <el-table-column label="创建时间" align="center" prop="createTime" width="160">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.createTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" align="center" class-name="small-padding fixed-width" width="120">
        <template slot-scope="scope">
          <el-button
            size="mini"
            type="text"
            icon="el-icon-edit"
            @click="handleUpdate(scope.row)"
            v-hasPermi="['tool:model:edit']"
          >修改</el-button>
          <el-button
            size="mini"
            type="text"
            icon="el-icon-delete"
            @click="handleDelete(scope.row)"
            v-hasPermi="['tool:model:remove']"
          >删除</el-button>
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

    <el-dialog
      :title="title"
      :visible.sync="open"
      width="640px"
      append-to-body
      custom-class="model-edit-dialog-fixed"
    >
      <div class="model-dialog-scroll">
      <el-form ref="form" :model="form" :rules="rules" label-width="140px">
        <el-form-item label="模型名称" prop="modelName">
          <el-input v-model="form.modelName" placeholder="请输入模型名称" />
        </el-form-item>
        <el-form-item label="API 地址" prop="modelUrl">
          <el-input v-model="form.modelUrl" placeholder="如 https://api.openai.com/v1 或 http://localhost:11434" />
        </el-form-item>
        <el-form-item label="API 密钥" prop="apiKey">
          <el-input v-model="form.apiKey" type="password" placeholder="OpenAI 等需填写，Ollama 可留空" show-password />
        </el-form-item>
        <el-form-item label="服务商" prop="providerName">
          <el-select v-model="form.providerName" placeholder="请选择服务商" style="width: 100%">
            <el-option
              v-for="dict in dict.type.ai_model_provider"
              :key="dict.value"
              :label="dict.label"
              :value="dict.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="模型类型" prop="modelType">
          <el-select v-model="form.modelType" placeholder="请选择模型类型" style="width: 100%">
            <el-option
              v-for="dict in dict.type.ai_model_type"
              :key="dict.value"
              :label="dict.label"
              :value="dict.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.modelType === 'chat'" label="多模态">
          <el-switch v-model="form.multimodal" active-text="是" inactive-text="否" />
          <span class="form-tip">开启后，对话模式与工作模式上传的图片将直接交给模型识别，不进行 OCR；工作模式可使用 analyze_image。请确认所选模型确实支持视觉输入。</span>
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio
              v-for="dict in dict.type.ai_model_status"
              :key="dict.value"
              :label="dict.value"
            >{{ dict.label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="配置 JSON" prop="config">
          <el-input
            v-model="form.config"
            type="textarea"
            :rows="10"
            :placeholder="configJsonPlaceholder"
            @blur="formatConfigJsonOnBlur"
          />
          <span class="form-tip">{{ configJsonTip }}</span>
        </el-form-item>
        <el-form-item label="模型描述" prop="modelDesc">
          <el-input v-model="form.modelDesc" type="textarea" placeholder="请输入描述" />
        </el-form-item>
      </el-form>
      </div>
      <div slot="footer" class="dialog-footer">
        <el-button type="primary" @click="submitForm">确 定</el-button>
        <el-button @click="cancel">取 消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listModel, getModel, addModel, updateModel, delModel, changeModelStatus } from "@/api/tool/model"

/** 各模型类型 config 示例（新建时预填，编辑时不覆盖已有 config） */
const CONFIG_EXAMPLES = {
  chat: `{
  "maxTokens": 4096,
  "maxContextChars": 300000,
  "maxContextTokens": 524288,
  "temperature": 0.7,
  "thinking": {
    "type": "enabled"
  },
  "chat_template_kwargs": {
    "thinking": true
  },
  "toolOutput": {
    "maxCharsPerResult": 40000,
    "keepHeadChars": 24000,
    "keepTailChars": 12000,
    "maxCharsPerRun": 400000,
    "maxResultTokenRatio": 0.05,
    "maxRunTokenRatio": 0.40,
    "softDegradeRatio": 0.25,
    "softMaxCharsPerResult": 4000,
    "softMaxResultTokenRatio": 0.01
  },
  "contextCompaction": {
    "enabled": true,
    "triggerRatio": 0.90,
    "targetRatio": 0.50,
    "hardCeilingRatio": 0.60,
    "keepRecentToolPairs": 4,
    "maxCompactionsPerRun": 3,
    "summaryMaxChars": 4000
  }
}`,
  image2text: `{
  "temperature": 0,
  "maxTokens": 4096,
  "maxContextTokens": 8192
}`,
  embedding: `{}`,
  rerank: `{
  "maxRerankCandidates": 32,
  "rerank_min_score": 0
}`,
  web_search: `{
  "search_engine": "search_pro",
  "count": 5,
  "rerank_min_score": 0
}`,
  speech2text: `{
  "authMode": "new",
  "asrMode": "stream",
  "streamResourceId": "volc.seedasr.sauc.duration"
}`,
  skill: `{
  "maxTokens": 4096,
  "maxContextChars": 12000
}`
}

const CONFIG_TIPS = {
  chat: '对话模型：maxContextChars 为字符级上下文上限（128k token 模型通常填 256000~384000），附件/KB/历史注入量会随此值缩放；maxContextTokens 为 token 容量，未配置时默认 524288（512K）。toolOutput 控制工作模式工具输出预算，contextCompaction 控制工具循环上下文压缩；不填则使用全局默认值。maxTokens、temperature 等亦写在此 JSON。智能体对话默认使用「id 最小」的已启用 chat 模型，若有多条 chat 模型请确认 glm 为默认或仅启用 glm。',
  image2text: 'OCR / 图生文：temperature=0；maxContextTokens 填模型总上下文；maxTokens 须小于总上下文（建议 4096）。',
  embedding: '向量模型：维度等扩展参数写在此 JSON 中（若工厂支持）。',
  rerank: '重排模型：maxRerankCandidates、rerank_min_score 等。',
  web_search: '联网检索：search_engine、count、rerank_min_score 等。',
  speech2text: '语音转文字：新版控制台 api_key 填 API Key；config 设 authMode=new、asrMode=stream、streamResourceId=volc.seedasr.sauc.duration；旧版 file 模式填 resourceId=volc.seedasr.auc。',
  skill: '技能对话：maxTokens、maxContextChars 等。'
}

export default {
  name: "AiModel",
  dicts: ['ai_model_type', 'ai_model_status', 'ai_model_provider'],
  data() {
    return {
      loading: true,
      ids: [],
      single: true,
      multiple: true,
      showSearch: true,
      total: 0,
      modelList: [],
      title: "",
      open: false,
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        modelName: undefined,
        modelType: undefined,
        status: undefined
      },
      form: {},
      rules: {
        modelName: [
          { required: true, message: "模型名称不能为空", trigger: "blur" }
        ],
        modelUrl: [
          { required: true, message: "API 地址不能为空", trigger: "blur" }
        ],
        providerName: [
          { required: true, message: "请选择服务商", trigger: "change" }
        ],
        modelType: [
          { required: true, message: "请选择模型类型", trigger: "change" }
        ]
      }
    }
  },
  computed: {
    configJsonPlaceholder() {
      const t = this.form && this.form.modelType
      return (t && CONFIG_EXAMPLES[t]) || '可选。须为 JSON 对象，如 {"maxTokens":4096}'
    },
    configJsonTip() {
      const t = this.form && this.form.modelType
      return (t && CONFIG_TIPS[t]) || '所有模型扩展配置统一在此 JSON 中维护；留空表示无额外配置。失焦时自动格式化。'
    }
  },
  watch: {
    'form.modelType'(val) {
      if (!this.open || !this.form) return
      const cfg = String(this.form.config || '').trim()
      if (cfg) return
      if (val && CONFIG_EXAMPLES[val]) {
        this.form.config = CONFIG_EXAMPLES[val]
      }
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      listModel(this.queryParams).then(response => {
        this.modelList = response.rows
        this.total = Number(response.total)
        this.loading = false
      })
    },
    cancel() {
      this.open = false
      this.reset()
    },
    reset() {
      this.form = {
        id: undefined,
        modelName: undefined,
        modelUrl: undefined,
        apiKey: undefined,
        modelDesc: undefined,
        providerName: undefined,
        modelType: undefined,
        multimodal: false,
        status: "0",
        config: undefined
      }
      this.resetForm("form")
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.resetForm("queryForm")
      this.handleQuery()
    },
    handleSelectionChange(selection) {
      this.ids = selection.map(item => item.id)
      this.single = selection.length !== 1
      this.multiple = !selection.length
    },
    handleAdd() {
      this.reset()
      this.open = true
      this.title = "新增模型"
    },
    prettyPrintJsonText(raw) {
      if (raw == null || raw === '') {
        return null
      }
      const s = String(raw).trim()
      if (!s) {
        return null
      }
      try {
        const p = JSON.parse(s)
        if (p !== null && typeof p === 'object') {
          return JSON.stringify(p, null, 2)
        }
      } catch (_) {
        return null
      }
      return null
    },
    formatConfigJsonOnBlur() {
      if (!this.form) return
      const raw = String(this.form.config || '').trim()
      if (!raw) return
      const pretty = this.prettyPrintJsonText(raw)
      if (pretty != null) {
        this.form.config = pretty
      }
    },
    normalizeConfigForForm(config) {
      if (config == null || config === '') {
        return undefined
      }
      if (typeof config === 'object') {
        return JSON.stringify(config, null, 2)
      }
      const pretty = this.prettyPrintJsonText(config)
      return pretty != null ? pretty : String(config)
    },
    handleUpdate(row) {
      this.reset()
      const id = row.id || this.ids[0]
      getModel(id).then(response => {
        const data = response.data || {}
        this.form = { ...data }
        this.form.config = this.normalizeConfigForForm(this.form.config)
        this.open = true
        this.title = "修改模型"
      })
    },
    parseConfigForSubmit(raw) {
      const trimmed = typeof raw === 'string' ? raw.trim() : ''
      if (!trimmed) {
        return null
      }
      let parsed
      try {
        parsed = JSON.parse(trimmed)
      } catch (e) {
        throw new Error('配置 JSON 格式错误，请检查逗号、冒号或引号')
      }
      if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
        throw new Error('配置须为 JSON 对象（不能以数组开头）')
      }
      return JSON.stringify(parsed)
    },
    submitForm() {
      this.$refs["form"].validate(valid => {
        if (!valid) return
        const payload = { ...this.form }
        // 多模态仅对对话模型生效，避免切换类型后残留 true
        if (payload.modelType !== 'chat') {
          payload.multimodal = false
        }
        try {
          payload.config = this.parseConfigForSubmit(payload.config)
        } catch (e) {
          this.$modal.msgError(e.message || '配置 JSON 无效')
          return
        }
        if (payload.id != undefined) {
          updateModel(payload).then(() => {
            this.$modal.msgSuccess("修改成功")
            this.open = false
            this.getList()
          })
        } else {
          addModel(payload).then(() => {
            this.$modal.msgSuccess("新增成功")
            this.open = false
            this.getList()
          })
        }
      })
    },
    handleDelete(row) {
      const modelIds = row.id ? [row.id] : this.ids
      this.$modal.confirm('是否确认删除选中的模型？').then(() => {
        return delModel(modelIds)
      }).then(() => {
        this.getList()
        this.$modal.msgSuccess("删除成功")
      }).catch(() => {})
    },
    handleStatusChange(row) {
      const status = row.status
      const text = status === "1" ? "启用" : "停用"
      this.$modal.confirm('确认要' + text + '「' + row.modelName + '」吗？').then(() => {
        return changeModelStatus(row.id, status)
      }).then(() => {
        this.$modal.msgSuccess(text + "成功")
        this.getList()
      }).catch(() => {
        row.status = row.status === "1" ? "0" : "1"
      })
    }
  }
}
</script>

<style lang="scss" scoped>
.form-tip {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
  white-space: normal;
  word-break: break-word;
  line-height: 1.5;
}
.model-query-form {
  .el-form-item {
    margin-right: 16px;
    margin-bottom: 12px;
  }
}

.model-dialog-scroll {
  height: 520px;
  max-height: unquote("calc(92vh - 198px)");
  overflow-x: hidden;
  overflow-y: auto;
  padding-right: 4px;
  box-sizing: border-box;
  scrollbar-width: thin;
  scrollbar-color: rgba(0, 0, 0, 0.35) transparent;

  ::v-deep .el-form-item__label {
    white-space: nowrap;
    line-height: 1.35;
  }
}
.model-dialog-scroll::-webkit-scrollbar {
  width: 5px;
}
.model-dialog-scroll::-webkit-scrollbar-track {
  background: transparent;
}
.model-dialog-scroll::-webkit-scrollbar-thumb {
  background-color: rgba(0, 0, 0, 0.25);
  border-radius: 4px;
}
</style>

<style lang="scss">
.model-edit-dialog-fixed.el-dialog {
  margin-top: 6vh !important;
  margin-bottom: 6vh;
  display: flex;
  flex-direction: column;
  max-height: 92vh;
}
.model-edit-dialog-fixed .el-dialog__header {
  flex-shrink: 0;
}
.model-edit-dialog-fixed .el-dialog__body {
  padding: 10px 20px 12px;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.model-edit-dialog-fixed .el-dialog__footer {
  flex-shrink: 0;
}
</style>
