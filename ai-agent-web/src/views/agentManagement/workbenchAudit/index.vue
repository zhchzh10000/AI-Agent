<template>
  <div class="audit-page">
    <el-card shadow="never" class="audit-filter-card">
      <div slot="header" class="audit-card-header">
        <div>
          <span class="audit-title">工作台运行审计</span>
          <span class="audit-subtitle">查看每次运行的耗时、工具调用与步骤明细</span>
        </div>
        <el-button size="mini" icon="el-icon-refresh" @click="getList">刷新</el-button>
      </div>

      <el-form :inline="true" :model="query" size="small" @submit.native.prevent>
        <el-form-item label="运行 ID">
          <el-input v-model="query.runId" clearable placeholder="支持模糊查询" style="width: 220px" />
        </el-form-item>
        <el-form-item label="用户">
          <el-input v-model="query.userKey" clearable placeholder="用户名" style="width: 140px" />
        </el-form-item>
        <el-form-item label="会话 ID">
          <el-input v-model="query.sessionId" clearable placeholder="数字 ID" style="width: 130px" />
        </el-form-item>
        <el-form-item label="智能体 ID">
          <el-input v-model="query.agentId" clearable placeholder="数字 ID" style="width: 120px" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable placeholder="全部" style="width: 120px">
            <el-option v-for="s in statusOptions" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="开始时间">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            value-format="yyyy-MM-dd"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 240px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" size="small" icon="el-icon-search" @click="handleQuery">查询</el-button>
          <el-button size="small" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column label="开始时间" width="160">
          <template slot-scope="{ row }">{{ formatDate(row.startedAt || row.createTime) }}</template>
        </el-table-column>
        <el-table-column prop="userKey" label="用户" width="120" show-overflow-tooltip />
        <el-table-column label="会话" min-width="180" show-overflow-tooltip>
          <template slot-scope="{ row }">
            <span v-if="row.sessionTitle">{{ row.sessionTitle }}</span>
            <span v-else class="audit-muted">未命名会话</span>
            <span class="audit-muted"> #{{ row.sessionId }}</span>
          </template>
        </el-table-column>
        <el-table-column label="智能体" min-width="130" show-overflow-tooltip>
          <template slot-scope="{ row }">
            {{ row.agentName || ('#' + row.agentId) }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template slot-scope="{ row }">
            <el-tag size="mini" :type="statusTagType(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="toolCalls" label="工具次数" width="90" align="center" />
        <el-table-column label="耗时" width="100" align="right">
          <template slot-scope="{ row }">{{ formatDuration(row.elapsedMs) }}</template>
        </el-table-column>
        <el-table-column label="运行 ID" min-width="240" show-overflow-tooltip>
          <template slot-scope="{ row }">
            <span class="audit-run-id">{{ row.runId }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center" fixed="right">
          <template slot-scope="{ row }">
            <el-button type="text" size="mini" @click="openDetail(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="audit-pagination">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :current-page="query.pageNum"
          :page-size="query.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </el-card>

    <el-drawer
      :visible.sync="detailVisible"
      title="运行详情"
      size="72%"
      @close="detail = null"
    >
      <div v-loading="detailLoading" class="audit-detail">
        <template v-if="detail">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="运行 ID" :span="2">{{ detail.runId }}</el-descriptions-item>
            <el-descriptions-item label="用户">{{ detail.userKey }}</el-descriptions-item>
            <el-descriptions-item label="会话">
              {{ detail.sessionTitle || '未命名会话' }} #{{ detail.sessionId }}
            </el-descriptions-item>
            <el-descriptions-item label="智能体">{{ detail.agentName || ('#' + detail.agentId) }}</el-descriptions-item>
            <el-descriptions-item label="模型">{{ detail.modelName || '-' }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag size="mini" :type="statusTagType(detail.status)">{{ statusText(detail.status) }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="阶段">{{ detail.phase || '-' }}</el-descriptions-item>
            <el-descriptions-item label="工具次数">{{ detail.toolCalls }}</el-descriptions-item>
            <el-descriptions-item label="耗时">{{ formatDuration(detail.elapsedMs) }}</el-descriptions-item>
            <el-descriptions-item label="开始时间">{{ formatDate(detail.startedAt) }}</el-descriptions-item>
            <el-descriptions-item label="结束时间">{{ formatDate(detail.finishedAt) }}</el-descriptions-item>
            <el-descriptions-item label="消息 ID">{{ detail.messageId || '-' }}</el-descriptions-item>
          </el-descriptions>

          <el-alert
            v-if="detail.errorMessage"
            class="audit-error"
            type="error"
            :closable="false"
            :title="detail.errorMessage"
          />

          <div class="audit-section">
            <h4>执行步骤（{{ (detail.steps || []).length }}）</h4>
            <el-table :data="detail.steps || []" border size="mini">
              <el-table-column type="expand">
                <template slot-scope="{ row }">
                  <div class="audit-step-io">
                    <div>
                      <div class="audit-io-label">入参</div>
                      <pre>{{ row.inputSummary || '-' }}</pre>
                    </div>
                    <div>
                      <div class="audit-io-label">输出</div>
                      <pre>{{ row.outputSummary || '-' }}</pre>
                    </div>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="seq" label="#" width="50" align="center" />
              <el-table-column prop="toolName" label="工具" width="160" show-overflow-tooltip />
              <el-table-column label="状态" width="90" align="center">
                <template slot-scope="{ row }">
                  <el-tag size="mini" :type="statusTagType(row.status)">{{ statusText(row.status) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="耗时" width="90" align="right">
                <template slot-scope="{ row }">{{ formatDuration(row.elapsedMs) }}</template>
              </el-table-column>
              <el-table-column label="开始时间" width="160">
                <template slot-scope="{ row }">{{ formatDate(row.startedAt) }}</template>
              </el-table-column>
              <el-table-column prop="inputSummary" label="入参摘要" show-overflow-tooltip />
            </el-table>
          </div>

          <div v-if="detail.assistantContentPreview" class="audit-section">
            <h4>回答预览</h4>
            <pre class="audit-preview">{{ detail.assistantContentPreview }}</pre>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script>
import { listAuditRuns, getAuditRun } from '@/api/agentWorkbench'

export default {
  name: 'WorkbenchAudit',
  data() {
    return {
      loading: false,
      rows: [],
      total: 0,
      dateRange: [],
      query: {
        runId: '',
        userKey: '',
        sessionId: '',
        agentId: '',
        status: '',
        pageNum: 1,
        pageSize: 20
      },
      statusOptions: [
        { value: 'RUNNING', label: '运行中' },
        { value: 'CANCELLING', label: '取消中' },
        { value: 'DONE', label: '已完成' },
        { value: 'CANCELLED', label: '已取消' },
        { value: 'FAILED', label: '失败' }
      ],
      detailVisible: false,
      detailLoading: false,
      detail: null
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      const params = { ...this.query }
      if (this.dateRange && this.dateRange.length === 2) {
        params.beginTime = this.dateRange[0]
        params.endTime = this.dateRange[1]
      }
      Object.keys(params).forEach(key => {
        if (params[key] === '' || params[key] == null) delete params[key]
      })
      listAuditRuns(params).then(res => {
        this.rows = res.rows || []
        this.total = Number(res.total || 0)
      }).catch(() => {
        this.rows = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    handleQuery() {
      this.query.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.query = {
        runId: '',
        userKey: '',
        sessionId: '',
        agentId: '',
        status: '',
        pageNum: 1,
        pageSize: 20
      }
      this.dateRange = []
      this.getList()
    },
    handleSizeChange(size) {
      this.query.pageSize = size
      this.query.pageNum = 1
      this.getList()
    },
    handleCurrentChange(page) {
      this.query.pageNum = page
      this.getList()
    },
    openDetail(row) {
      if (!row || !row.runId) return
      this.detailVisible = true
      this.detailLoading = true
      this.detail = null
      getAuditRun(row.runId).then(res => {
        this.detail = res.data || null
      }).catch(() => {
        this.detail = null
      }).finally(() => {
        this.detailLoading = false
      })
    },
    statusText(status) {
      const map = {
        RUNNING: '运行中',
        CANCELLING: '取消中',
        DONE: '已完成',
        CANCELLED: '已取消',
        FAILED: '失败'
      }
      return map[status] || status || '-'
    },
    statusTagType(status) {
      const map = {
        RUNNING: '',
        CANCELLING: 'warning',
        DONE: 'success',
        CANCELLED: 'info',
        FAILED: 'danger'
      }
      return map[status] != null ? map[status] : 'info'
    },
    formatDuration(ms) {
      if (ms == null || ms === '') return '-'
      const value = Number(ms)
      if (Number.isNaN(value) || value <= 0) return '-'
      if (value < 1000) return value + 'ms'
      if (value < 60000) return (value / 1000).toFixed(1) + 's'
      const minutes = Math.floor(value / 60000)
      const seconds = Math.round((value % 60000) / 1000)
      return minutes + 'm' + seconds + 's'
    },
    formatDate(value) {
      if (!value) return '-'
      return String(value).replace('T', ' ').slice(0, 19)
    }
  }
}
</script>

<style scoped lang="scss">
.audit-page {
  padding: 16px;

  .audit-filter-card {
    margin-bottom: 12px;
  }

  .audit-card-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }

  .audit-title {
    font-size: 16px;
    font-weight: 600;
    color: #1f2937;
  }

  .audit-subtitle {
    margin-left: 10px;
    font-size: 12px;
    color: #9ca3af;
  }

  .audit-muted {
    color: #9ca3af;
    font-size: 12px;
  }

  .audit-run-id {
    font-family: Consolas, Monaco, monospace;
    font-size: 12px;
    color: #475569;
  }

  .audit-pagination {
    margin-top: 12px;
    text-align: right;
  }

  .audit-detail {
    padding: 0 16px 24px;
  }

  .audit-error {
    margin-top: 12px;
  }

  .audit-section {
    margin-top: 18px;

    h4 {
      margin: 0 0 10px;
      font-size: 14px;
      color: #374151;
    }
  }

  .audit-step-io {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
    padding: 8px 16px;

    pre {
      margin: 4px 0 0;
      padding: 8px;
      max-height: 220px;
      overflow: auto;
      background: #f8fafc;
      border: 1px solid #e5e7eb;
      border-radius: 4px;
      font-size: 12px;
      white-space: pre-wrap;
      word-break: break-all;
    }
  }

  .audit-io-label {
    font-size: 12px;
    color: #64748b;
  }

  .audit-preview {
    margin: 0;
    padding: 10px 12px;
    max-height: 320px;
    overflow: auto;
    background: #f8fafc;
    border: 1px solid #e5e7eb;
    border-radius: 4px;
    font-size: 12px;
    white-space: pre-wrap;
    word-break: break-word;
  }
}
</style>
