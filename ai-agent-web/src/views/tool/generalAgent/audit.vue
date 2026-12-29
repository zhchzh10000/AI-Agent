<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" label-width="88px">
      <el-form-item label="账号" prop="userKey">
        <el-input v-model="queryParams.userKey" placeholder="登录用户名" clearable @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="逐轮来源" prop="requestSource">
        <el-select v-model="queryParams.requestSource" placeholder="全部" clearable>
          <el-option label="Web" value="platform" />
          <el-option label="三方 API" value="api" />
        </el-select>
      </el-form-item>
      <el-form-item label="创建时间">
        <el-date-picker
          v-model="dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          value-format="yyyy-MM-dd HH:mm:ss"
          style="width: 360px"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="sessionList" border>
      <el-table-column label="会话ID" prop="id" width="110" align="center" />
      <el-table-column label="标题" prop="title" min-width="180" show-overflow-tooltip />
      <el-table-column label="账号" prop="userKey" width="140" show-overflow-tooltip />
      <el-table-column label="首次来源" prop="source" width="100" align="center" />
      <el-table-column label="状态" width="90" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.deleted && Number(scope.row.deleted) > 0" type="info" size="mini">已删除</el-tag>
          <el-tag v-else type="success" size="mini">正常</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="创建时间" width="168" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.createTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" width="168" align="center">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.updateTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button size="mini" type="text" icon="el-icon-view" @click="handleView(scope.row)">查看消息</el-button>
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

    <el-dialog title="会话消息审计" :visible.sync="detailOpen" width="1200px" append-to-body>
      <div style="margin-bottom: 10px; color: #606266">
        会话：{{ currentSession && currentSession.title }}（{{ currentSession && currentSession.userKey }}）
      </div>
      <el-table v-loading="detailLoading" :data="messages" border max-height="560">
        <el-table-column label="序号" prop="messageOrder" width="70" align="center" />
        <el-table-column label="角色" prop="role" width="90" align="center" />
        <el-table-column label="逐轮来源" prop="requestSource" width="100" align="center">
          <template slot-scope="scope">{{ scope.row.requestSource || '未知' }}</template>
        </el-table-column>
        <el-table-column label="内容" prop="content" min-width="260" show-overflow-tooltip />
        <el-table-column label="最终知识库" prop="selectedKnowledgeIds" min-width="140" show-overflow-tooltip />
        <el-table-column label="命中文档" prop="documentIds" min-width="140" show-overflow-tooltip />
        <el-table-column label="模型" prop="chatModelName" width="120" show-overflow-tooltip />
        <el-table-column label="联网" width="70" align="center">
          <template slot-scope="scope">{{ scope.row.usedWebSearch === 1 ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column label="引用JSON" prop="referencesJson" min-width="220" show-overflow-tooltip />
      </el-table>
    </el-dialog>
  </div>
</template>

<script>
import { listGeneralAuditSessions, getGeneralAuditMessages } from '@/api/generalAgent'

export default {
  name: 'GeneralAgentAudit',
  data () {
    return {
      loading: false,
      sessionList: [],
      total: 0,
      dateRange: [],
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        userKey: '',
        requestSource: ''
      },
      detailOpen: false,
      detailLoading: false,
      messages: [],
      currentSession: null
    }
  },
  created () {
    this.getList()
  },
  methods: {
    getList () {
      this.loading = true
      const params = { ...this.queryParams }
      if (this.dateRange && this.dateRange.length === 2) {
        params.beginTime = this.dateRange[0]
        params.endTime = this.dateRange[1]
      }
      listGeneralAuditSessions(params).then(res => {
        this.sessionList = (res && res.rows) || []
        this.total = (res && res.total) || 0
      }).finally(() => {
        this.loading = false
      })
    },
    handleQuery () {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery () {
      this.dateRange = []
      this.queryParams = {
        pageNum: 1,
        pageSize: 10,
        userKey: '',
        requestSource: ''
      }
      this.getList()
    },
    handleView (row) {
      this.currentSession = row
      this.detailOpen = true
      this.detailLoading = true
      this.messages = []
      getGeneralAuditMessages(row.id).then(res => {
        this.messages = (res && res.data) || []
      }).finally(() => {
        this.detailLoading = false
      })
    }
  }
}
</script>
