<template>
  <div class="app-container failed-docs-page">
    <div class="filter-bar">
      <el-form :inline="true" size="small" class="filter-form" @submit.native.prevent>
        <el-form-item label="文件类型">
          <el-select v-model="query.docType" placeholder="全部" clearable style="width: 130px" @change="handleSearch">
            <el-option label="PDF" value="pdf" />
            <el-option label="XLSX" value="xlsx" />
            <el-option label="DOC" value="doc" />
            <el-option label="DOCX" value="docx" />
            <el-option label="PPTX" value="pptx" />
            <el-option label="IMAGE" value="image" />
            <el-option label="TEXT" value="text" />
          </el-select>
        </el-form-item>
        <el-form-item label="文件名称">
          <el-input
            v-model="query.title"
            placeholder="请输入文件名称"
            clearable
            style="width: 220px"
            maxlength="100"
            @keyup.enter.native="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" @click="handleSearch">搜索</el-button>
          <el-button icon="el-icon-refresh" @click="handleReset">重置</el-button>
          <el-button
            type="danger"
            icon="el-icon-refresh"
            :disabled="!selected.length || reprocessLoading"
            :loading="reprocessLoading"
            @click="handleBatchReprocess"
          >批量处理<span v-if="selected.length">（{{ selected.length }}）</span></el-button>
        </el-form-item>
      </el-form>
      <el-button size="small" icon="el-icon-refresh-right" :loading="loading" class="filter-refresh-btn" @click="loadList">刷新</el-button>
    </div>

    <div class="table-wrapper">
      <el-table
        ref="table"
        v-loading="loading"
        :data="list"
        :height="tableHeight"
        row-key="id"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="48" align="center" />
        <el-table-column type="index" label="序号" width="55" align="center" />
        <el-table-column label="名称" prop="title" min-width="200" header-align="center" align="left" show-overflow-tooltip>
          <template slot-scope="scope">
            <div class="name-cell link" @click="locateDoc(scope.row)">
              <img :src="docIcon(scope.row.docType)" alt="" class="doc-icon">
              <span class="title-text">{{ scope.row.title || '—' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="类型" prop="docType" width="90" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" type="info">{{ scope.row.docType || '—' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="所属一级目录" prop="parentName" min-width="120" align="center" show-overflow-tooltip />
        <el-table-column label="所属二级目录" prop="knowledgeName" min-width="120" align="center" show-overflow-tooltip />
        <el-table-column label="部门" prop="deptName" width="100" align="center" show-overflow-tooltip />
        <el-table-column label="创建人" prop="createByName" width="100" align="center" show-overflow-tooltip>
          <template slot-scope="scope">
            <span>{{ scope.row.createByName || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="失败时间" prop="updateTime" width="170" align="center">
          <template slot-scope="scope">
            <span>{{ parseTime(scope.row.updateTime) || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="失败原因" width="100" align="center">
          <template slot-scope="scope">
            <el-button
              v-if="scope.row.processError"
              type="text"
              size="mini"
              class="error-link"
              @click="openErrorDialog(scope.row)"
            >查看</el-button>
            <span v-else class="text-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button
              type="text"
              size="mini"
              :loading="reprocessingId === scope.row.id"
              :disabled="reprocessLoading || (reprocessingId != null && reprocessingId !== scope.row.id)"
              @click="handleReprocessOne(scope.row)"
            >重新处理</el-button>
            <el-button type="text" size="mini" @click="locateDoc(scope.row)">定位</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <pagination
          v-show="total > 0"
          :total="total"
          :page.sync="query.pageNum"
          :limit.sync="query.pageSize"
          @pagination="loadList"
        />
      </div>
    </div>

    <el-dialog
      title="失败原因"
      :visible.sync="errorDialogVisible"
      width="520px"
      append-to-body
      @close="closeErrorDialog"
    >
      <div class="error-dialog-meta" v-if="errorDialogTitle">
        <span class="error-dialog-label">文档：</span>{{ errorDialogTitle }}
      </div>
      <div class="error-dialog-body">{{ errorDialogContent || '—' }}</div>
      <span slot="footer" class="dialog-footer">
        <el-button type="primary" size="small" @click="errorDialogVisible = false">关 闭</el-button>
      </span>
    </el-dialog>
  </div>
</template>

<script>
import { listFailedDocuments, rehandle } from '@/api/knowledgeBaseManagement'
import { parseTime } from '@/utils/ruoyi'

export default {
  name: 'FailedDocuments',
  data() {
    return {
      loading: false,
      reprocessLoading: false,
      reprocessingId: null,
      list: [],
      total: 0,
      selected: [],
      batchLimit: 30,
      tableHeight: 480,
      query: {
        pageNum: 1,
        pageSize: 10,
        deptId: undefined,
        title: '',
        docType: ''
      },
      errorDialogVisible: false,
      errorDialogTitle: '',
      errorDialogContent: '',
      _resizeHandler: null
    }
  },
  created() {
    const q = this.$route.query || {}
    if (q.deptId != null && q.deptId !== '') {
      this.query.deptId = Number(q.deptId) || q.deptId
    }
    this.loadList()
  },
  mounted() {
    this.updateTableHeight()
    this._resizeHandler = () => this.updateTableHeight()
    window.addEventListener('resize', this._resizeHandler)
  },
  beforeDestroy() {
    if (this._resizeHandler) {
      window.removeEventListener('resize', this._resizeHandler)
    }
  },
  methods: {
    parseTime,
    docIcon(type) {
      const t = (type || '').toLowerCase()
      if (t === 'pptx' || t === 'ppt') return require('../../assets/images/pptx.png')
      if (t === 'pdf') return require('../../assets/images/PDF.png')
      if (t === 'docx' || t === 'doc') return require('../../assets/images/docx.png')
      if (t === 'xlsx' || t === 'xls') return require('../../assets/images/xlsx.png')
      return require('../../assets/images/text.png')
    },
    handleSearch() {
      this.query.pageNum = 1
      this.loadList()
    },
    handleReset() {
      this.query.title = ''
      this.query.docType = ''
      this.query.pageNum = 1
      this.loadList()
    },
    updateTableHeight() {
      this.$nextTick(() => {
        const wrap = this.$el && this.$el.querySelector('.table-wrapper')
        if (!wrap) return
        const pagination = wrap.querySelector('.pagination-wrap')
        const paginationH = pagination ? pagination.offsetHeight : 52
        const h = wrap.clientHeight - paginationH
        this.tableHeight = Math.max(240, Math.floor(h))
        this.$nextTick(() => {
          const table = this.$refs.table
          if (table && typeof table.doLayout === 'function') {
            table.doLayout()
          }
        })
      })
    },
    loadList() {
      this.loading = true
      const params = {
        pageNum: this.query.pageNum,
        pageSize: this.query.pageSize
      }
      if (this.query.deptId != null && this.query.deptId !== '') {
        params.deptId = this.query.deptId
      }
      if (this.query.title) params.title = this.query.title.trim()
      if (this.query.docType) params.docType = this.query.docType
      listFailedDocuments(params).then(res => {
        if (res && res.code == 200 && res.data) {
          this.list = res.data.rows || []
          this.total = Number(res.data.total) || 0
        } else {
          this.list = []
          this.total = 0
        }
        this.selected = []
        this.$nextTick(() => {
          if (this.$refs.table) this.$refs.table.clearSelection()
          this.updateTableHeight()
        })
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    onSelectionChange(rows) {
      this.selected = rows || []
    },
    handleReprocessOne(row) {
      if (!row || !row.id) return
      this.$confirm('确定重新处理该失败文档吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        this.reprocessingId = row.id
        rehandle(row.id).then(res => {
          if (res && res.code == 200) {
            this.$message.success('已提交重新处理')
            this.loadList()
          } else {
            this.$message.error((res && res.msg) || '重新处理失败')
          }
        }).catch(() => {
          this.$message.error('重新处理失败')
        }).finally(() => {
          this.reprocessingId = null
        })
      }).catch(() => {})
    },
    handleBatchReprocess() {
      const rows = this.selected || []
      if (!rows.length) {
        this.$message.warning('请先勾选要重新处理的文档')
        return
      }
      if (rows.length > this.batchLimit) {
        this.$message.warning(`单次最多批量处理 ${this.batchLimit} 个文档，请分批执行`)
        return
      }
      this.$confirm(`确定重新处理选中的 ${rows.length} 个失败文档吗？`, '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        this.reprocessLoading = true
        let ok = 0
        let fail = 0
        const tasks = rows.map(r => rehandle(r.id).then(res => {
          if (res && res.code == 200) { ok++ } else { fail++ }
        }).catch(() => { fail++ }))
        Promise.all(tasks).finally(() => {
          this.reprocessLoading = false
          if (fail === 0) {
            this.$message.success(`已提交 ${ok} 个文档重新处理`)
          } else {
            this.$message.warning(`已提交 ${ok} 个，失败 ${fail} 个`)
          }
          this.loadList()
        })
      }).catch(() => {})
    },
    locateDoc(row) {
      if (!row || !row.parentId || !row.knowledgeId) {
        this.$message.warning('该文档缺少目录信息，无法定位')
        return
      }
      sessionStorage.setItem('allKnowledgePageResetDocFilters', '1')
      this.$router.push({
        path: '/knowledgeBaseManagement/allKnowledgePage',
        query: {
          parentId: row.parentId,
          knowledgeId: row.knowledgeId,
          locateDoc: row.id,
          locateTitle: row.title || ''
        }
      })
    },
    openErrorDialog(row) {
      this.errorDialogTitle = (row && row.title) || ''
      this.errorDialogContent = (row && row.processError) || ''
      this.errorDialogVisible = true
    },
    closeErrorDialog() {
      this.errorDialogTitle = ''
      this.errorDialogContent = ''
    }
  }
}
</script>

<style lang="scss" scoped>
.failed-docs-page.app-container {
  margin: 20px;
  padding: 20px;
  height: calc(100vh - 90px);
  box-sizing: border-box;
  overflow: hidden;
  background: #fff;
  display: flex;
  flex-direction: column;
}

.filter-bar {
  flex-shrink: 0;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;

  .filter-form {
    flex: 1;
    min-width: 0;
    margin-bottom: 0;

    ::v-deep .el-form-item {
      margin-bottom: 10px;
    }

    ::v-deep .el-form-item__content {
      display: inline-flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 8px;
    }
  }

  .filter-refresh-btn {
    flex-shrink: 0;
    margin-top: 2px;
  }
}

.table-wrapper {
  flex: 1 1 auto;
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;

  ::v-deep .el-table::before,
  ::v-deep .el-table::after {
    display: none;
  }
}

.pagination-wrap {
  flex-shrink: 0;
  padding: 12px 0 0;
  display: flex;
  justify-content: flex-end;
}

.name-cell {
  display: flex;
  align-items: center;
  cursor: pointer;

  &.link:hover .title-text {
    color: #409eff;
  }

  .doc-icon {
    width: 18px;
    height: 18px;
    margin-right: 8px;
    flex-shrink: 0;
  }

  .title-text {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.error-link {
  color: #f56c6c !important;
}

.error-dialog-meta {
  margin-bottom: 12px;
  font-size: 13px;
  color: #606266;
  word-break: break-all;

  .error-dialog-label {
    color: #909399;
  }
}

.error-dialog-body {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
  font-size: 13px;
  color: #303133;
  max-height: 360px;
  overflow-y: auto;
  padding: 12px;
  background: #f5f7fa;
  border-radius: 4px;
}

.text-muted {
  color: #c0c4cc;
}

@media (max-width: 768px) {
  .failed-docs-page.app-container {
    margin: 10px;
    padding: 12px;
    height: calc(100vh - 70px);
  }
}
</style>
